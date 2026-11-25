package com.bikeride.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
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

@OptIn(ExperimentalMaterial3Api::class)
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
        topBar = {
            TopAppBar(
                title = { Text("Settings & Alerts") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("KYC Verification", style = MaterialTheme.typography.titleMedium)
                        val kycText = when {
                            state.kycStatus == null -> "Checking..."
                            !state.kycStatus!!.kycRequired -> "Bypassed for MVP (${state.kycStatus!!.kycStatus.name})"
                            else -> "Status: ${state.kycStatus!!.kycStatus.name}"
                        }
                        Text(kycText, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onOpenKyc) {
                            Text("Manage Govt ID Verification")
                        }
                    }
                }
            }

            item {
                Text("Recent Ride Alerts", style = MaterialTheme.typography.titleMedium)
            }

            if (state.notifications.isEmpty()) {
                item {
                    Text(
                        "No join requests or cancellation alerts yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.notifications, key = { it.id }) { alert ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(alert.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(alert.body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { viewModel.onIntent(SettingsIntent.SignOut) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text("Sign Out")
                }
            }
        }
    }
}

val settingsModule = module {
    viewModel { SettingsViewModel(get(), get()) }
}
