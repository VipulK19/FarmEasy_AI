package com.example.farmeasy

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.farmeasy.feature.notifications.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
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

class MainActivity : ComponentActivity(), com.razorpay.PaymentResultWithDataListener {
    internal var paymentResult by mutableStateOf<Triple<String,String?,String?>?>(null)
    private var pendingOrder: String? = null
    private var inboxRequest by mutableStateOf(false)

    internal fun pay(id:String, key:String, gateway:String, amount:Long) {
        require(key.startsWith("rzp_test_") && gateway.startsWith("order_"))
        pendingOrder=id
        com.razorpay.Checkout().apply {
            setKeyID(key)
            open(this@MainActivity, org.json.JSONObject().apply {
                put("name","FarmEasy test store")
                put("order_id",gateway)
                put("amount",amount)
                put("currency","INR")
                put("retry", org.json.JSONObject().put("enabled",false))
            })
        }
    }

    override fun onPaymentSuccess(paymentId:String?, data:com.razorpay.PaymentData?) {
        pendingOrder?.let { paymentResult=Triple(it,paymentId,data?.signature) }
        pendingOrder=null
    }

    override fun onPaymentError(code:Int, response:String?, data:com.razorpay.PaymentData?) {
        pendingOrder?.let { paymentResult=Triple(it,null,null) }
        pendingOrder=null
    }

    override fun onSaveInstanceState(outState:Bundle) {
        outState.putString("shop_pending",pendingOrder)
        super.onSaveInstanceState(outState)
    }

    private var emailReturnCount by mutableStateOf(0)
    private var linkFailed by mutableStateOf(false)
    private var googleError by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OPEN_INBOX) inboxRequest = true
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
        inboxRequest = intent.action == OPEN_INBOX && savedInstanceState == null
        pendingOrder=savedInstanceState?.getString("shop_pending")
        enableEdgeToEdge()

        val app = application as FarmEasyApplication

        // Start keystore, HTTP client and session work alongside the first frame.
        val startup = lifecycleScope.async(Dispatchers.IO) {
            val failed = app.auth.restore().isFailure
            app.auth.getCurrentFarmer().value?.let { app.containerFor(it) }
            failed
        }
        setContent {
            var restoring by remember { mutableStateOf(true) }
            var restoreFailed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                restoreFailed = startup.await()
                restoring = false
                handleAuthCallback(intent)
            }
            com.example.farmeasy.ui.components.LaunchSurface(restoring, savedInstanceState == null) {
                val farmer by app.auth.getCurrentFarmer().collectAsStateWithLifecycle()
                val signedIn = farmer
                if (signedIn == null) {
                    LaunchedEffect(restoring,restoreFailed) {
                        if (!restoring && !restoreFailed && app.auth.signedInIdentity.value == null) {
                            AlertSync.stop(app)
                            app.releaseContainer()
                        }
                    }
                    val language = getSharedPreferences("farmeasy_prefs", MODE_PRIVATE).getString("app_language", null) ?: "English"
                    androidx.compose.runtime.CompositionLocalProvider(com.example.farmeasy.ui.LocalAppLanguage provides language) {
                    FarmEasyTheme(darkTheme = isSystemInDarkTheme()) {
                        PhoneAuthScreen(app.auth, restoring, restoreFailed, googleError, emailReturnCount, linkFailed) { uri: Uri ->
                            googleError = null
                            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                        }
                    }
                    }
                    return@LaunchSurface
                }
                key(signedIn.id) {
                    val container = remember(signedIn.id) { app.containerFor(signedIn) }
                    val preferences by container.preferencesRepository.getPreferences().collectAsStateWithLifecycle(
                        initialValue = com.example.farmeasy.domain.model.UserPreferences()
                    )
                    val useDarkTheme = preferences.isDarkMode || isSystemInDarkTheme()
                    val requestAlerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                    LaunchedEffect(signedIn.id,preferences.selectedLanguage) {
                        if (!signedIn.isDemoUser) {
                            val settings = getSharedPreferences("farmeasy_prefs",MODE_PRIVATE)
                            if (android.os.Build.VERSION.SDK_INT >= 33 && !settings.getBoolean("asked_alerts",false)) {
                                settings.edit().putBoolean("asked_alerts",true).apply()
                                requestAlerts.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                                withContext(Dispatchers.IO) { AlertSync.watch(app,signedIn) }
                            }
                        }
                    }
                    FarmEasyTheme(darkTheme = useDarkTheme) {
                        androidx.compose.runtime.CompositionLocalProvider(com.example.farmeasy.ui.LocalAppLanguage provides preferences.selectedLanguage) {
                            FarmEasyNavGraph(appContainer = container, openInbox = inboxRequest, consumed = { inboxRequest = false })
                        }
                    }
                }
            }
        }
    }
}
