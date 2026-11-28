package com.bikeride.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.bikeride.core.model.AppearanceMode
import com.bikeride.core.datastore.RideSettings
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Scaffold
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.bikeride.core.auth.AuthService
import com.bikeride.core.auth.createPlatformAuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.database.databaseModule
import com.bikeride.core.datastore.AppPreferencesRepository
import com.bikeride.core.datastore.createPlatformAppPreferences
import com.bikeride.core.designsystem.BikeRideTheme
import com.bikeride.core.location.createPlatformLocationProvider
import com.bikeride.core.maps.PlacesSearchClient
import com.bikeride.core.maps.createPlatformPlacesSearchClient
import com.bikeride.core.network.BikeRideApi
import com.bikeride.core.network.KtorBikeRideApi
import com.bikeride.feature.activeride.ActiveRideRoute
import com.bikeride.feature.activeride.activeRideModule
import com.bikeride.feature.auth.AuthRoute
import com.bikeride.feature.auth.authModule
import com.bikeride.feature.home.HomeRoute
import com.bikeride.feature.home.RideDetailRoute
import com.bikeride.feature.home.homeModule
import com.bikeride.feature.hostride.HostRideRoute
import com.bikeride.feature.ridenow.RideNowRoute
import com.bikeride.feature.ridenow.rideNowModule
import com.bikeride.feature.hostride.hostRideModule
import com.bikeride.feature.kyc.KycGateResult
import com.bikeride.feature.kyc.KycGateUseCase
import com.bikeride.feature.kyc.KycVerificationRoute
import com.bikeride.feature.kyc.kycModule
import com.bikeride.feature.onboarding.OnboardingRoute
import com.bikeride.feature.onboarding.onboardingModule
import com.bikeride.feature.profile.ProfileRoute
import com.bikeride.feature.profile.profileModule
import com.bikeride.feature.settings.SettingsRoute
import com.bikeride.feature.settings.settingsModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import androidx.compose.runtime.CompositionLocalProvider
import com.bikeride.core.maps.LocalMapLayer
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.outlined.Navigation
import org.koin.compose.KoinContext
import org.koin.compose.koinInject
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

sealed interface AppRoute {
    @Serializable data object Onboarding : AppRoute
    @Serializable data object Auth : AppRoute
    @Serializable data class Profile(val onboardingMode: Boolean = false) : AppRoute
    @Serializable data object Home : AppRoute
    @Serializable data class RideDetail(val rideId: String) : AppRoute
    @Serializable data class ActiveRide(val rideId: String) : AppRoute
    @Serializable data object HostRide : AppRoute
    @Serializable data object RideNow : AppRoute
    @Serializable data object Settings : AppRoute
    @Serializable data object KycVerification : AppRoute
}

fun appCoreModule(apiBaseUrl: String): Module = module {
    single<AuthService> { createPlatformAuthService() }
    single<AppPreferencesRepository> { createPlatformAppPreferences() }
    single { createPlatformLocationProvider() }
    single<BikeRideApi> { KtorBikeRideApi(baseUrl = apiBaseUrl, authService = get()) }
    single<PlacesSearchClient> { createPlatformPlacesSearchClient(fallbackApi = get()) }
}

const val DEFAULT_API_BASE_URL: String = "http://192.168.1.151:8000"

/**
 * Starts the global Koin container once per process. Must be called from the platform entry
 * point (Android `Application.onCreate`, iOS before creating the root view controller) so the
 * DI graph survives Activity/Composition recreation.
 */
fun initKoin(apiBaseUrl: String = DEFAULT_API_BASE_URL) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin {
        modules(
            appCoreModule(apiBaseUrl),
            databaseModule,
            onboardingModule,
            authModule,
            profileModule,
            kycModule,
            homeModule,
            hostRideModule,
            rideNowModule,
            activeRideModule,
            settingsModule,
        )
    }
}

@Composable
fun BikeRideApp() {
    KoinContext {
        val preferences: AppPreferencesRepository = koinInject()
        val rideSettings by preferences.rideSettings.collectAsState(initial = RideSettings())
        val darkTheme = when (rideSettings.appearance) {
            AppearanceMode.SYSTEM -> isSystemInDarkTheme()
            AppearanceMode.LIGHT -> false
            AppearanceMode.DARK -> true
        }
        BikeRideTheme(darkTheme = darkTheme) {
            CompositionLocalProvider(LocalMapLayer provides rideSettings.mapLayer) {
                AppNavGraph()
            }
        }
    }
}

@Composable
private fun AppNavGraph() {
    val navController = rememberNavController()
    val preferences: AppPreferencesRepository = koinInject()
    val authService: AuthService = koinInject()
    val api: BikeRideApi = koinInject()
    val kycGate: KycGateUseCase = koinInject()
    val scope = rememberCoroutineScope()

    var startDestination by remember { mutableStateOf<AppRoute?>(null) }

    LaunchedEffect(Unit) {
        val onboarded = preferences.hasCompletedOnboarding.first()
        val session = authService.currentSession.value
        // The link may have been opened while the app was closed: re-check before asking again.
        val emailVerified = session?.isEmailVerified != false ||
            (authService.refreshEmailVerification() as? AppResult.Success)?.data == true
        startDestination = when {
            !onboarded -> AppRoute.Onboarding
            session == null || !emailVerified -> AppRoute.Auth
            else -> {
                val profile = (api.getMyProfile() as? AppResult.Success)?.data
                if (profile?.isProfileComplete == true) AppRoute.Home else AppRoute.Profile(onboardingMode = true)
            }
        }
    }

    val start = startDestination
    if (start == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = backStackEntry?.let { entry ->
        val route = entry.destination.route ?: return@let null
        MainTab.entries.firstOrNull { it.matches(route) }
            // Onboarding profile completion is a gated flow, not the Profile tab.
            ?.takeUnless { it == MainTab.PROFILE && entry.toRoute<AppRoute.Profile>().onboardingMode }
    }
    // Hosting a planned ride and starting a ride now both pass the KYC gate first.
    val openGated: (MainTab) -> Unit = { tab ->
        scope.launch {
            when (kycGate()) {
                is KycGateResult.Allowed -> if (tab == MainTab.HOST) {
                    navController.navigate(AppRoute.HostRide)
                } else {
                    navController.navigate(tab.route) {
                        popUpTo<AppRoute.Home> { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                KycGateResult.VerificationRequired -> navController.navigate(AppRoute.KycVerification)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (currentTab != null) {
                MainBottomBar(
                    current = currentTab,
                    onSelect = { tab ->
                        when (tab) {
                            MainTab.HOST, MainTab.RIDE_NOW -> openGated(tab)
                            else -> navController.navigate(tab.route) {
                                popUpTo<AppRoute.Home> { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                )
            }
        },
    ) { shellPadding ->
    NavHost(
        navController = navController,
        startDestination = start,
        modifier = Modifier
            .fillMaxSize()
            .padding(shellPadding)
            .consumeWindowInsets(shellPadding),
    ) {
        composable<AppRoute.Onboarding> {
            OnboardingRoute(
                onFinished = {
                    navController.navigate(AppRoute.Auth) {
                        popUpTo<AppRoute.Onboarding> { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.Auth> {
            AuthRoute(
                onNavigateToProfileSetup = {
                    navController.navigate(AppRoute.Profile(onboardingMode = true)) {
                        popUpTo<AppRoute.Auth> { inclusive = true }
                    }
                },
                onNavigateToHome = {
                    navController.navigate(AppRoute.Home) {
                        popUpTo<AppRoute.Auth> { inclusive = true }
                    }
                },
            )
        }

        composable<AppRoute.Profile> { entry ->
            val args = entry.toRoute<AppRoute.Profile>()
            ProfileRoute(
                showBackButton = args.onboardingMode,
                onboardingMode = args.onboardingMode,
                onBack = {
                    if (!navController.popBackStack()) {
                        scope.launch {
                            if (args.onboardingMode) {
                                authService.signOut()
                            }
                            navController.navigate(AppRoute.Auth) {
                                popUpTo<AppRoute.Profile> { inclusive = true }
                            }
                        }
                    }
                },
                onSaved = {
                    if (args.onboardingMode) {
                        navController.navigate(AppRoute.Home) {
                            popUpTo<AppRoute.Profile> { inclusive = true }
                        }
                    } else {
                        navController.navigate(AppRoute.Home) {
                            popUpTo<AppRoute.Home> { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
            )
        }

        composable<AppRoute.Home> {
            val pendingInviteLink by DeepLinkInbox.pendingInviteLink.collectAsState()
            HomeRoute(
                pendingInviteLink = pendingInviteLink,
                onInviteLinkConsumed = DeepLinkInbox::consume,
                onOpenRideDetail = { rideId -> navController.navigate(AppRoute.RideDetail(rideId)) },
                onOpenActiveRide = { rideId -> navController.navigate(AppRoute.ActiveRide(rideId)) },
                onSignedOut = {
                    navController.navigate(AppRoute.Auth) {
                        popUpTo<AppRoute.Home> { inclusive = true }
                    }
                },
                onRequireKyc = { navController.navigate(AppRoute.KycVerification) },
            )
        }

        composable<AppRoute.RideDetail> { entry ->
            val args = entry.toRoute<AppRoute.RideDetail>()
            RideDetailRoute(
                rideId = args.rideId,
                onBack = { navController.popBackStack() },
                onOpenLiveMap = { rideId -> navController.navigate(AppRoute.ActiveRide(rideId)) },
                onRequireKyc = { navController.navigate(AppRoute.KycVerification) },
            )
        }

        composable<AppRoute.ActiveRide> { entry ->
            val args = entry.toRoute<AppRoute.ActiveRide>()
            ActiveRideRoute(
                rideId = args.rideId,
                onBack = { navController.popBackStack() },
            )
        }

        composable<AppRoute.HostRide> {
            HostRideRoute(
                onBack = { navController.popBackStack() },
                onRideCreated = { rideId ->
                    navController.navigate(AppRoute.RideDetail(rideId)) {
                        popUpTo<AppRoute.HostRide> { inclusive = true }
                    }
                },
                onRequireKyc = { navController.navigate(AppRoute.KycVerification) },
            )
        }

        composable<AppRoute.RideNow> {
            RideNowRoute(
                onOpenLiveRide = { rideId ->
                    navController.navigate(AppRoute.ActiveRide(rideId)) {
                        popUpTo<AppRoute.Home>()
                    }
                },
                onRequireKyc = { navController.navigate(AppRoute.KycVerification) },
            )
        }

        composable<AppRoute.Settings> {
            SettingsRoute(
                onBack = { navController.popBackStack() },
                showBackButton = false,
                onOpenKyc = { navController.navigate(AppRoute.KycVerification) },
                onSignedOut = {
                    navController.navigate(AppRoute.Auth) {
                        popUpTo<AppRoute.Home> { inclusive = true }
                    }
                },
            )
        }

        composable<AppRoute.KycVerification> {
            KycVerificationRoute(
                onBack = { navController.popBackStack() },
                onCompleted = { navController.popBackStack() },
            )
        }
    }
    }
}

/** Top-level destinations shown in the bottom navigation bar. HOST is an action, not a tab. */
private enum class MainTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val route: AppRoute,
) {
    EXPLORE("Explore", Icons.Outlined.Explore, Icons.Filled.Explore, AppRoute.Home),
    RIDE_NOW("Ride now", Icons.Outlined.Navigation, Icons.Filled.Navigation, AppRoute.RideNow),
    HOST("Host", Icons.Outlined.AddCircleOutline, Icons.Filled.AddCircle, AppRoute.HostRide),
    PROFILE("Profile", Icons.Outlined.Person, Icons.Filled.Person, AppRoute.Profile(onboardingMode = false)),
    SETTINGS("Settings", Icons.Outlined.Settings, Icons.Filled.Settings, AppRoute.Settings);

    /** Type-safe route patterns are "<serialName>" optionally followed by "/{arg}" or "?arg={arg}". */
    fun matches(route: String): Boolean {
        val name = when (this) {
            EXPLORE -> AppRoute.Home.serializer().descriptor.serialName
            PROFILE -> AppRoute.Profile.serializer().descriptor.serialName
            SETTINGS -> AppRoute.Settings.serializer().descriptor.serialName
            RIDE_NOW -> AppRoute.RideNow.serializer().descriptor.serialName
            HOST -> return false
        }
        return route == name || route.startsWith("$name/") || route.startsWith("$name?")
    }
}

@Composable
private fun MainBottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    // Insets are applied on the outer Surface so the bar itself can stay compact (64dp)
    // while remaining above the system navigation bar (bottom or side in landscape).
    Surface(color = MaterialTheme.colorScheme.surface) {
        NavigationBar(
            modifier = Modifier
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(64.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0),
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == current
                NavigationBarItem(
                    selected = selected,
                    onClick = { if (!selected) onSelect(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.icon,
                            contentDescription = tab.label,
                        )
                    },
                    label = null,
                    alwaysShowLabel = false,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}
