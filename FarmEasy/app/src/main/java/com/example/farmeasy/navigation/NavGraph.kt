package com.example.farmeasy.navigation

import com.example.farmeasy.ui.components.*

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
import com.example.farmeasy.feature.tools.*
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
    openInbox: Boolean = false,
    consumed: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Home.route

    val isOnline by appContainer.networkMonitor.isOnline.collectAsStateWithLifecycle(initialValue = true)

    val factory = remember(appContainer) { AppViewModelFactory(appContainer) }

    val bottomNavRoutes = setOf(
        Screen.Home.route,
        Screen.Marketplace.route,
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

    androidx.compose.runtime.LaunchedEffect(openInbox,currentRoute) {
        if (openInbox && navBackStackEntry != null) {
            navigate(Screen.Notifications.route)
            consumed()
        }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            if ((currentRoute in bottomNavRoutes && currentRoute != Screen.Marketplace.route) || currentRoute == Screen.Chatbot.route) {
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
                    startDestination = Screen.Home.route,
                    enterTransition = { FarmMotion.enter() }, exitTransition = { FarmMotion.leave() },
                    popEnterTransition = { FarmMotion.enter(true) }, popExitTransition = { FarmMotion.leave(true) }
                ) {
                    // Dashboard
                    composable(Screen.Home.route) {
                        val viewModel: DashboardViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        val alerts by remember(appContainer) { appContainer.notificationRepository.getNotifications() }
                            .collectAsStateWithLifecycle(initialValue = emptyList())
                        DashboardScreen(
                            unread = alerts.count { !it.isRead },
                            uiState = uiState,
                            onEvent = viewModel::onEvent,
                            onNavigate = ::navigate
                        )
                    }

                    // AI Chatbot
                    composable(Screen.Chatbot.route) {
                        val viewModel: ChatViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AnimatedScreenTransition(uiState.loadingChat, Skeleton.Chat) {
                            ChatScreen(
                                uiState = uiState,
                                onEvent = viewModel::onEvent
                            )
                        }
                    }

                    // Farm & Crops
                    composable(Screen.FarmList.route) {
                        val viewModel: FarmViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AnimatedScreenTransition(uiState.loadingFarms, Skeleton.Farms) {
                            FarmListScreen(
                                uiState = uiState,
                                onEvent = viewModel::onEvent,
                                onNavigateToAddFarm = { navController.navigate(Screen.AddEditFarm.route) }
                            )
                        }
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

                    composable(Screen.Mandi.route) { MandiScreen { navController.popBackStack() } }
                    listOf(Screen.Calendar, Screen.Expenses).forEach { tool ->
                        composable(tool.route) {
                            val model: FarmViewModel = viewModel(factory = factory)
                            val farm by model.uiState.collectAsStateWithLifecycle()
                            val users = remember(appContainer) { appContainer.authRepository.getCurrentFarmer() }
                            val farmer by users.collectAsStateWithLifecycle(initialValue = null)
                            farmer?.let { user ->
                                val owner = com.example.farmeasy.BuildConfig.SUPABASE_URL + "/" + user.id
                                key(owner) {
                                    SeasonScreen(owner, tool == Screen.Expenses, farm, model::onEvent) {
                                        navController.popBackStack()
                                    }
                                }
                            }
                        }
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
                        AnimatedScreenTransition(uiState.loadingAdvice, Skeleton.Advice) {
                            RecommendationScreen(
                                uiState = uiState,
                                onEvent = viewModel::onEvent,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // Schemes
                    composable(Screen.Schemes.route) {
                        val viewModel: SchemeViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AnimatedScreenTransition(uiState.loadingSchemes, Skeleton.Schemes) {
                            SchemesScreen(
                                uiState = uiState,
                                onEvent = viewModel::onEvent,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // Loans
                    composable(Screen.Loans.route) {
                        val viewModel: SchemeViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AnimatedScreenTransition(uiState.loadingLoans, Skeleton.Loans) {
                            LoansScreen(
                                uiState = uiState,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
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
                        MarketplaceScreen(viewModel, appBar = { FarmEasyBottomNavigation(currentRoute, ::navigate) }) { navController.popBackStack() }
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
                        AnimatedScreenTransition(uiState.loadingInbox, Skeleton.Inbox) {
                            NotificationsScreen(
                                uiState = uiState,
                                onEvent = viewModel::onEvent,
                                onTip = { destination ->
                                    navigate(when (destination) {
                                        "weather" -> Screen.Weather
                                        "scan" -> Screen.DiseaseDetection
                                        "ask" -> Screen.Chatbot
                                        "market" -> Screen.Marketplace
                                        "farm" -> Screen.FarmList
                                        else -> Screen.Home
                                    }.route)
                                },
                                onMarket = { navigate(Screen.Marketplace.route) },
                                onWeather = { navigate(Screen.Weather.route) },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }

                    // Profile
                    composable(Screen.Profile.route) {
                        val viewModel: ProfileViewModel = viewModel(factory = factory)
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        AnimatedScreenTransition(uiState.loadingProfile, Skeleton.Profile) {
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
}
