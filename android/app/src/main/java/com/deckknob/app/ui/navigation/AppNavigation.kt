package com.deckknob.app.ui.navigation

import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.deckknob.app.ui.auth.LoginScreen
import com.deckknob.app.ui.auth.RegisterScreen
import com.deckknob.app.ui.main.MainScreen
import com.deckknob.app.ui.onboarding.OnboardingScreen
import com.deckknob.app.util.DeckKnobLogger

@Composable
fun AppNavigation(
    windowSizeClass: WindowSizeClass,
    viewModel: NavigationViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val authState by viewModel.authState.collectAsState()

    var wasAuthenticated by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(authState.isAuthenticated) {
        val isAuth = authState.isAuthenticated
        DeckKnobLogger.d(DeckKnobLogger.Tag.NAV, "Stage 10: Navigation effect evaluated: isAuth=$isAuth, wasAuth=$wasAuthenticated")

        if (wasAuthenticated == true && !isAuth) {
            // Explicit transition from authenticated to unauthenticated (logout)
            DeckKnobLogger.i(DeckKnobLogger.Tag.NAV, "Stage 10: User logged out -> navigating to login")
            navController.navigate("login") {
                popUpTo(0) { inclusive = true }
            }
        } else if (wasAuthenticated == false && isAuth) {
            // Explicit transition from unauthenticated to authenticated (login success)
            DeckKnobLogger.i(DeckKnobLogger.Tag.NAV, "Stage 10: User logged in -> navigating to main")
            navController.navigate("main") {
                popUpTo("login") { inclusive = true }
            }
        }
        wasAuthenticated = isAuth
    }

    val startDestination = if (authState.isAuthenticated) "main" else "login"

    NavHost(navController = navController, startDestination = startDestination) {
        composable("login") {
            LoginScreen(
                onLoginSuccess = {
                    DeckKnobLogger.i(DeckKnobLogger.Tag.NAV, "Stage 10: Navigation destination selected from onLoginSuccess: navigating to main")
                    navController.navigate("main") {
                        popUpTo("login") { inclusive = true }
                    }
                },
                onRegisterClick = {
                    navController.navigate("register")
                }
            )
        }
        composable("register") {
            RegisterScreen(
                onRegisterSuccess = {
                    navController.navigate("onboarding") {
                        popUpTo("register") { inclusive = true }
                    }
                },
                onBackToLogin = { navController.popBackStack() }
            )
        }
        composable("onboarding") {
            OnboardingScreen(
                onFinished = {
                    navController.navigate("main") {
                        popUpTo("onboarding") { inclusive = true }
                    }
                }
            )
        }
        composable("main") {
            val pendingNotification by viewModel.pendingNotification.collectAsState()
            val inAppAlert by viewModel.inAppAlert.collectAsState()
            val quotaTelemetry by viewModel.quotaTelemetry.collectAsState()
            val whatsNewAnnouncement by viewModel.whatsNewAnnouncement.collectAsState()
            val showWhatsNewDialog by viewModel.showWhatsNewDialog.collectAsState()
            val lifecycleOwner = LocalLifecycleOwner.current

            LaunchedEffect(authState.userId) {
                viewModel.evaluateWhatsNewForUser(authState.userId)
            }

            DisposableEffect(lifecycleOwner, authState.userId) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.startForegroundObservers(authState.userId)
                        Lifecycle.Event.ON_PAUSE,
                        Lifecycle.Event.ON_STOP -> viewModel.stopForegroundObservers()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    viewModel.startForegroundObservers(authState.userId)
                }
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    viewModel.stopForegroundObservers()
                }
            }

            MainScreen(
                windowSizeClass = windowSizeClass,
                currentUserId = authState.userId,
                pendingNotification = pendingNotification,
                inAppAlert = inAppAlert,
                quotaWarningMessage = quotaTelemetry.quotaWarningMessage,
                whatsNewAnnouncement = whatsNewAnnouncement,
                showWhatsNewDialog = showWhatsNewDialog,
                activeScreenTracker = viewModel.activeScreenTracker,
                onResolveNotificationDestination = { payload, uid ->
                    viewModel.resolveValidatedDestination(payload, uid)
                },
                onConsumeNotification = { notificationId ->
                    viewModel.consumeNotification(notificationId)
                },
                onOpenInAppAlert = { payload ->
                    viewModel.openInAppAlert(payload)
                },
                onDismissInAppAlert = {
                    viewModel.dismissInAppAlert()
                },
                onDismissQuotaWarning = {
                    viewModel.dismissQuotaWarning()
                },
                onDismissWhatsNew = {
                    viewModel.dismissWhatsNew(authState.userId)
                },
                onLogout = {
                    viewModel.logout()
                }
            )
        }
    }
}
