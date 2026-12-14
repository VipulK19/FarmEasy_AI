package com.example.farmeasy.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.example.farmeasy.di.AppContainer
import com.example.farmeasy.feature.auth.*
import com.example.farmeasy.feature.chatbot.*
import com.example.farmeasy.feature.dashboard.*
import com.example.farmeasy.feature.dealer.*
import com.example.farmeasy.feature.disease.*
import com.example.farmeasy.feature.farm.*
import com.example.farmeasy.feature.marketplace.*
import com.example.farmeasy.feature.notifications.*
import com.example.farmeasy.feature.profile.*
import com.example.farmeasy.feature.recommendations.*
import com.example.farmeasy.feature.schemes.*
import com.example.farmeasy.feature.soil.*
import com.example.farmeasy.feature.voice.*
import com.example.farmeasy.feature.weather.*
import com.example.farmeasy.ui.components.FarmEasyBottomNavigation
import com.example.farmeasy.ui.components.NetworkStatusIndicator

@Composable
fun FarmEasyNavGraph(
    appContainer: AppContainer,
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Home.route

    val isOnline by appContainer.networkMonitor.isOnline.collectAsStateWithLifecycle(initialValue = true)

    val factory = remember(appContainer) { AppViewModelFactory(appContainer) }

    val bottomNavRoutes = setOf(
        Screen.Home.route,
        Screen.Chatbot.route,
        Screen.FarmList.route,
        Screen.Services.route,
        Screen.Profile.route
    )

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun navigate(route: String) {
        focus.clearFocus(force = true)
        keyboard?.hide()
        val from = navController.currentDestination?.route
        if (route == from) return
        if (route in bottomNavRoutes) {
            if (from == Screen.VoiceAssistant.route) navController.popBackStack()
            if (navController.currentDestination?.route == route) return
            if (route == Screen.Home.route && navController.popBackStack(route, inclusive = false, saveState = true)) return
            navController.navigate(route) {
                popUpTo(Screen.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = route != Screen.Home.route
            }
        } else {
            navController.navigate(route) {
                if (from == Screen.VoiceAssistant.route) {
                    popUpTo(Screen.VoiceAssistant.route) { inclusive = true }
                }
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            if (currentRoute in bottomNavRoutes) {
                FarmEasyBottomNavigation(currentRoute, ::navigate)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            NetworkStatusIndicator(isOnline = isOnline)

            Box(modifier = Modifier.weight(1f)) {
                NavHost(
                    navController = navController,
                    startDestination = Screen.Home.route
                ) {
                    // Dashboard
                    composable(Screen.Home.route) {
                        val viewModel: DashboardViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        DashboardScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigate = ::navigate
                        )
                    }

                    // AI Chatbot
                    composable(Screen.Chatbot.route) {
                        val viewModel: ChatViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        ChatScreen(
                            uiState = uiState,
                            suggestedQuestions = viewModel.suggestedQuestions,
                            onEvent = viewModel::onEvent
                        )
                    }

                    // Farm & Crops
                    composable(Screen.FarmList.route) {
                        val viewModel: FarmViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        FarmListScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateToAddFarm = { navController.navigate(Screen.AddEditFarm.route) }
                        )
                    }

                    composable(Screen.AddEditFarm.route) {
                        val viewModel: FarmViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AddEditFarmScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Services Hub
                    composable(Screen.Services.route) {
                        ServicesScreen(
                            onNavigate = ::navigate
                        )
                    }

                    // Crop Disease Detection
                    composable(Screen.DiseaseDetection.route) {
                        val viewModel: DiseaseViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        DiseaseDetectionScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Soil Health
                    composable(Screen.SoilAssessment.route) {
                        val viewModel: SoilViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        SoilAssessmentScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Recommendations
                    composable(Screen.Recommendations.route) {
                        val viewModel: RecommendationViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        RecommendationScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Schemes
                    composable(Screen.Schemes.route) {
                        val viewModel: SchemeViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        SchemesScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Loans
                    composable(Screen.Loans.route) {
                        val viewModel: SchemeViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        LoansScreen(
                            uiState = uiState,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Dealer Locator
                    composable(Screen.Dealers.route) {
                        val viewModel: DealerViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        DealerLocatorScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Marketplace
                    composable(Screen.Marketplace.route) {
                        val viewModel: MarketplaceViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        MarketplaceScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToCart = { navController.navigate(Screen.Cart.route) }
                        )
                    }

                    composable(Screen.Cart.route) {
                        val viewModel: MarketplaceViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        CartScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Weather
                    composable(Screen.Weather.route) {
                        val viewModel: WeatherViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        WeatherScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Voice Assistant
                    composable(Screen.VoiceAssistant.route) {
                        val viewModel: VoiceViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        VoiceAssistantScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigate = ::navigate,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Notifications
                    composable(Screen.Notifications.route) {
                        val viewModel: NotificationViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        NotificationsScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    // Profile
                    composable(Screen.Profile.route) {
                        val viewModel: ProfileViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        ProfileScreen(
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onLoggedOut = {}
                        )
                    }
                }
            }
        }
    }
}
