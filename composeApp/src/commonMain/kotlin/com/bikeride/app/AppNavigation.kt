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
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.core.module.Module
import org.koin.dsl.module

sealed interface AppRoute {
    @Serializable data object Onboarding : AppRoute
    @Serializable data object Auth : AppRoute
    @Serializable data class Profile(val onboardingMode: Boolean = false) : AppRoute
    @Serializable data object Home : AppRoute
    @Serializable data class RideDetail(val rideId: String) : AppRoute
    @Serializable data class ActiveRide(val rideId: String) : AppRoute
    @Serializable data object HostRide : AppRoute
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

@Composable
fun BikeRideApp(apiBaseUrl: String = "http://192.168.1.151:8000") {
    KoinApplication(
        application = {
            modules(
                appCoreModule(apiBaseUrl),
                databaseModule,
                onboardingModule,
                authModule,
                profileModule,
                kycModule,
                homeModule,
                hostRideModule,
                activeRideModule,
                settingsModule,
            )
        }
    ) {
        BikeRideTheme {
            AppNavGraph()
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
        startDestination = when {
            !onboarded -> AppRoute.Onboarding
            session == null -> AppRoute.Auth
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

    NavHost(navController = navController, startDestination = start) {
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
                showBackButton = true,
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
                        navController.popBackStack()
                    }
                },
            )
        }

        composable<AppRoute.Home> {
            HomeRoute(
                onOpenRideDetail = { rideId -> navController.navigate(AppRoute.RideDetail(rideId)) },
                onOpenActiveRide = { rideId -> navController.navigate(AppRoute.ActiveRide(rideId)) },
                onHostRide = {
                    scope.launch {
                        when (kycGate()) {
                            is KycGateResult.Allowed -> navController.navigate(AppRoute.HostRide)
                            KycGateResult.VerificationRequired -> navController.navigate(AppRoute.KycVerification)
                        }
                    }
                },
                onOpenProfile = { navController.navigate(AppRoute.Profile(onboardingMode = false)) },
                onOpenSettings = { navController.navigate(AppRoute.Settings) },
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

        composable<AppRoute.Settings> {
            SettingsRoute(
                onBack = { navController.popBackStack() },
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
