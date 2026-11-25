package com.bikeride.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.network.BikeRideApi
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

enum class AuthMethod { PHONE, EMAIL }

@Immutable
data class AuthUiState(
    val method: AuthMethod = AuthMethod.PHONE,
    val isSignUpMode: Boolean = false,
    val phoneNumber: String = "",
    val verificationId: String? = null,
    val smsCode: String = "",
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface AuthIntent {
    data class SelectMethod(val method: AuthMethod) : AuthIntent
    data object ToggleSignUpMode : AuthIntent
    data class PhoneChanged(val value: String) : AuthIntent
    data class OtpChanged(val value: String) : AuthIntent
    data class EmailChanged(val value: String) : AuthIntent
    data class PasswordChanged(val value: String) : AuthIntent
    data object SubmitPrimary : AuthIntent
}

sealed interface AuthEffect {
    data object NavigateToProfileSetup : AuthEffect
    data object NavigateToHome : AuthEffect
}

class AuthViewModel(
    private val authService: AuthService,
    private val api: BikeRideApi,
) : MviViewModel<AuthUiState, AuthIntent, AuthEffect>(AuthUiState()) {

    override fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.SelectMethod -> updateState {
                it.copy(method = intent.method, errorMessage = null, verificationId = null)
            }
            AuthIntent.ToggleSignUpMode -> updateState {
                it.copy(isSignUpMode = !it.isSignUpMode, errorMessage = null)
            }
            is AuthIntent.PhoneChanged -> updateState { it.copy(phoneNumber = intent.value, errorMessage = null) }
            is AuthIntent.OtpChanged -> updateState { it.copy(smsCode = intent.value, errorMessage = null) }
            is AuthIntent.EmailChanged -> updateState { it.copy(email = intent.value, errorMessage = null) }
            is AuthIntent.PasswordChanged -> updateState { it.copy(password = intent.value, errorMessage = null) }
            AuthIntent.SubmitPrimary -> handleSubmit()
        }
    }

    private fun handleSubmit() {
        val state = currentState
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null) }
            when (state.method) {
                AuthMethod.PHONE -> {
                    val verId = state.verificationId
                    if (verId == null) {
                        if (state.phoneNumber.trim().length < 7) {
                            updateState { it.copy(isLoading = false, errorMessage = "Enter a valid phone number with country code.") }
                            return@launch
                        }
                        when (val res = authService.sendPhoneOtp(state.phoneNumber)) {
                            is AppResult.Success -> updateState { it.copy(isLoading = false, verificationId = res.data) }
                            is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                        }
                    } else {
                        when (val res = authService.verifyPhoneOtp(verId, state.smsCode)) {
                            is AppResult.Success -> syncSessionAndRoute()
                            is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                        }
                    }
                }
                AuthMethod.EMAIL -> {
                    if (!state.email.contains("@") || state.password.length < 6) {
                        updateState {
                            it.copy(isLoading = false, errorMessage = "Enter a valid email and password (min 6 chars).")
                        }
                        return@launch
                    }
                    val res = if (state.isSignUpMode) {
                        authService.signUpWithEmail(state.email, state.password)
                    } else {
                        authService.signInWithEmail(state.email, state.password)
                    }
                    when (res) {
                        is AppResult.Success -> syncSessionAndRoute()
                        is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = res.error.message) }
                    }
                }
            }
        }
    }

    private suspend fun syncSessionAndRoute() {
        // Best-effort push token registration for host/rider alerts
        authService.getPushToken()?.let { token ->
            api.registerDeviceToken(token = token, platform = authService.platformName())
        }
        when (val profileResult = api.getMyProfile()) {
            is AppResult.Success -> {
                updateState { it.copy(isLoading = false) }
                if (profileResult.data.isProfileComplete) {
                    sendEffect(AuthEffect.NavigateToHome)
                } else {
                    sendEffect(AuthEffect.NavigateToProfileSetup)
                }
            }
            is AppResult.Error -> {
                updateState { it.copy(isLoading = false, errorMessage = profileResult.error.message) }
            }
        }
    }
}

@Composable
fun AuthRoute(
    onNavigateToProfileSetup: () -> Unit,
    onNavigateToHome: () -> Unit,
    viewModel: AuthViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                AuthEffect.NavigateToProfileSetup -> onNavigateToProfileSetup()
                AuthEffect.NavigateToHome -> onNavigateToHome()
            }
        }
    }
    AuthScreen(state = state, onIntent = viewModel::onIntent)
}

@Composable
fun AuthScreen(
    state: AuthUiState,
    onIntent: (AuthIntent) -> Unit,
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (state.isSignUpMode) "Create your rider account" else "Welcome back, Rider",
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sign in with Phone OTP or Email. A phone number is mandatory on your rider profile.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(
                    selected = state.method == AuthMethod.PHONE,
                    onClick = { onIntent(AuthIntent.SelectMethod(AuthMethod.PHONE)) },
                    label = { Text("Phone OTP") },
                )
                FilterChip(
                    selected = state.method == AuthMethod.EMAIL,
                    onClick = { onIntent(AuthIntent.SelectMethod(AuthMethod.EMAIL)) },
                    label = { Text("Email") },
                )
            }

            Spacer(Modifier.height(20.dp))

            if (state.method == AuthMethod.PHONE) {
                OutlinedTextField(
                    value = state.phoneNumber,
                    onValueChange = { onIntent(AuthIntent.PhoneChanged(it)) },
                    label = { Text("Phone Number (e.g. +919876543210)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.verificationId != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.smsCode,
                        onValueChange = { onIntent(AuthIntent.OtpChanged(it)) },
                        label = { Text("6-Digit OTP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                OutlinedTextField(
                    value = state.email,
                    onValueChange = { onIntent(AuthIntent.EmailChanged(it)) },
                    label = { Text("Email Address") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.password,
                    onValueChange = { onIntent(AuthIntent.PasswordChanged(it)) },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.errorMessage?.let { err ->
                Spacer(Modifier.height(12.dp))
                Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = { onIntent(AuthIntent.SubmitPrimary) },
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                } else {
                    Text(
                        when {
                            state.method == AuthMethod.PHONE && state.verificationId == null -> "Send OTP"
                            state.method == AuthMethod.PHONE -> "Verify & Continue"
                            state.isSignUpMode -> "Sign Up"
                            else -> "Sign In"
                        }
                    )
                }
            }

            if (state.method == AuthMethod.EMAIL) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { onIntent(AuthIntent.ToggleSignUpMode) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (state.isSignUpMode) "Already have an account? Sign In"
                        else "New to BikeRide? Create Account"
                    )
                }
            }
        }
    }
}

val authModule = module {
    viewModel { AuthViewModel(get(), get()) }
}
