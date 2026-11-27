package com.bikeride.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.model.KycAccessStatus
import com.bikeride.core.model.RideNotification
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Immutable
data class SettingsUiState(
    val kycStatus: KycAccessStatus? = null,
    val notifications: List<RideNotification> = emptyList(),
    val isLoading: Boolean = true,
)

sealed interface SettingsIntent {
    data object Load : SettingsIntent
    data object SignOut : SettingsIntent
}

sealed interface SettingsEffect {
    data object SignedOut : SettingsEffect
}

class SettingsViewModel(
    private val api: BikeRideApi,
    private val authService: AuthService,
) : MviViewModel<SettingsUiState, SettingsIntent, SettingsEffect>(SettingsUiState()) {

    init {
        onIntent(SettingsIntent.Load)
    }

    override fun onIntent(intent: SettingsIntent) {
        when (intent) {
            SettingsIntent.Load -> {
                viewModelScope.launch {
                    val kyc = (api.getKycStatus() as? AppResult.Success)?.data
                    val alerts = (api.getNotifications() as? AppResult.Success)?.data.orEmpty()
                    updateState { it.copy(kycStatus = kyc, notifications = alerts, isLoading = false) }
                }
            }
            SettingsIntent.SignOut -> {
                viewModelScope.launch {
                    authService.signOut()
                    sendEffect(SettingsEffect.SignedOut)
                }
            }
        }
    }
}

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenKyc: () -> Unit,
    onSignedOut: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { if (it is SettingsEffect.SignedOut) onSignedOut() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Settings & Alerts",
                subtitle = "Verification & ride activity",
                onBack = onBack,
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = layout.horizontalPadding, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "kyc_card") {
                        SectionCard(
                            title = "KYC Verification",
                            subtitle = "Government ID verification status",
                            icon = Icons.Default.VerifiedUser,
                        ) {
                            val kycText = when {
                                state.kycStatus == null -> "Checking..."
                                !state.kycStatus!!.kycRequired -> "Bypassed for MVP (${state.kycStatus!!.kycStatus.name})"
                                else -> "Status: ${state.kycStatus!!.kycStatus.name}"
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    text = kycText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenKyc,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Manage Govt ID Verification")
                            }
                        }
                    }

                    item(key = "alerts_header") {
                        Text(
                            text = "Recent Ride Alerts",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    if (state.notifications.isEmpty()) {
                        item(key = "alerts_empty") {
                            SectionCard(
                                title = "All caught up",
                                icon = Icons.Default.Notifications,
                            ) {
                                Text(
                                    text = "No join requests or cancellation alerts yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(state.notifications, key = { it.id }, contentType = { "alert" }) { alert ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(alert.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        alert.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "sign_out") {
                        Spacer(Modifier.height(10.dp))
                        PrimaryCtaButton(
                            text = "Sign Out",
                            onClick = { viewModel.onIntent(SettingsIntent.SignOut) },
                            icon = Icons.AutoMirrored.Filled.Logout,
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    }
                }
            }
        }
    }
}

val settingsModule = module {
    viewModel { SettingsViewModel(get(), get()) }
}
