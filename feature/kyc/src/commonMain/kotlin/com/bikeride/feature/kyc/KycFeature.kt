package com.bikeride.feature.kyc

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.designsystem.BikeRideTopBar
import com.bikeride.core.designsystem.CenteredResponsiveColumn
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.ResponsiveScreenContainer
import com.bikeride.core.designsystem.SectionCard
import com.bikeride.core.designsystem.StatusBanner
import com.bikeride.core.model.KycStatus
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

sealed interface KycGateResult {
    data class Allowed(val bypassedForMvp: Boolean) : KycGateResult
    data object VerificationRequired : KycGateResult
}

/**
 * Pluggable KYC verification check called before Hosting or Joining rides.
 * Automatically bypassed during MVP when backend `kyc_required = false`.
 */
class KycGateUseCase(
    private val api: BikeRideApi,
) {
    suspend operator fun invoke(): KycGateResult {
        return when (val status = api.getKycStatus()) {
            is AppResult.Success -> {
                if (status.data.isEligibleToRide) {
                    KycGateResult.Allowed(bypassedForMvp = !status.data.kycRequired)
                } else {
                    KycGateResult.VerificationRequired
                }
            }
            // Fallback to MVP bypass if status check cannot be completed offline
            is AppResult.Error -> KycGateResult.Allowed(bypassedForMvp = true)
        }
    }
}

@Immutable
data class KycUiState(
    val documentType: String = "DRIVERS_LICENSE",
    val documentReference: String = "",
    val status: KycStatus = KycStatus.UNVERIFIED,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface KycIntent {
    data class DocumentRefChanged(val value: String) : KycIntent
    data object Submit : KycIntent
}

sealed interface KycEffect {
    data object Submitted : KycEffect
}

class KycViewModel(
    private val api: BikeRideApi,
) : MviViewModel<KycUiState, KycIntent, KycEffect>(KycUiState()) {

    override fun onIntent(intent: KycIntent) {
        when (intent) {
            is KycIntent.DocumentRefChanged -> updateState {
                it.copy(documentReference = intent.value, errorMessage = null)
            }
            KycIntent.Submit -> {
                if (currentState.documentReference.trim().length < 4) {
                    updateState { it.copy(errorMessage = "Enter a valid document number.") }
                    return
                }
                viewModelScope.launch {
                    updateState { it.copy(isSubmitting = true, errorMessage = null) }
                    when (val res = api.submitKyc(currentState.documentType, currentState.documentReference)) {
                        is AppResult.Success -> {
                            updateState { it.copy(isSubmitting = false, status = res.data.kycStatus) }
                            sendEffect(KycEffect.Submitted)
                        }
                        is AppResult.Error -> updateState {
                            it.copy(isSubmitting = false, errorMessage = res.error.message)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KycVerificationRoute(
    onBack: () -> Unit,
    onCompleted: () -> Unit,
    viewModel: KycViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { if (it is KycEffect.Submitted) onCompleted() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BikeRideTopBar(
                title = "Rider KYC Verification",
                subtitle = "Verified riders keep group rides safe",
                onBack = onBack,
            )
        },
    ) { padding ->
        ResponsiveScreenContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { layout ->
            CenteredResponsiveColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding(),
                maxContentWidth = 600.dp,
                horizontalPadding = layout.horizontalPadding,
                verticalSpacing = 16.dp,
            ) {
                SectionCard(
                    title = "Government ID Verification",
                    subtitle = "Driver's License or National ID",
                    icon = Icons.Default.VerifiedUser,
                ) {
                    Text(
                        text = "Verify your Government ID (Driver's License) to host or join group bike rides.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.documentReference,
                        onValueChange = { viewModel.onIntent(KycIntent.DocumentRefChanged(it)) },
                        label = { Text("Driver's License / Govt ID Number") },
                        leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                        shape = ModernInputShape,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                state.errorMessage?.let { StatusBanner(message = it, isError = true) }

                PrimaryCtaButton(
                    text = "Submit for Verification",
                    onClick = { viewModel.onIntent(KycIntent.Submit) },
                    isLoading = state.isSubmitting,
                )
            }
        }
    }
}

val kycModule = module {
    factory { KycGateUseCase(get()) }
    viewModel { KycViewModel(get()) }
}
