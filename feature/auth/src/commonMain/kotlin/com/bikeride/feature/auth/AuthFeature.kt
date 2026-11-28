package com.bikeride.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bikeride.core.auth.AuthService
import com.bikeride.core.common.AppResult
import com.bikeride.core.common.MviViewModel
import com.bikeride.core.designsystem.BrandHeaderBrush
import com.bikeride.core.designsystem.ModernInputShape
import com.bikeride.core.designsystem.SystemBarIcons
import com.bikeride.core.designsystem.PrimaryCtaButton
import com.bikeride.core.designsystem.StatusBanner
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
    val confirmPassword: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** Friendly, non-error guidance (account created, verify your email, reset link sent). */
    val noticeMessage: String? = null,
)

sealed interface AuthIntent {
    data class SelectMethod(val method: AuthMethod) : AuthIntent
    data object ToggleSignUpMode : AuthIntent
    data class PhoneChanged(val value: String) : AuthIntent
    data class OtpChanged(val value: String) : AuthIntent
    data class EmailChanged(val value: String) : AuthIntent
    data class PasswordChanged(val value: String) : AuthIntent
    data class ConfirmPasswordChanged(val value: String) : AuthIntent
    data object TogglePasswordVisibility : AuthIntent
    data object ForgotPassword : AuthIntent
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

    init {
        // Opened with a signed-in but unverified email (e.g. app restart): ask them to verify, then sign in.
        authService.currentSession.value?.takeIf { !it.isEmailVerified }?.let { session ->
            viewModelScope.launch { authService.signOut() }
            updateState {
                it.copy(
                    method = AuthMethod.EMAIL,
                    email = session.email.orEmpty(),
                    noticeMessage = "Please verify your email first. Tap the link we sent to ${session.email}, then sign in.",
                )
            }
        }
    }

    override fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.SelectMethod -> updateState {
                it.copy(method = intent.method, errorMessage = null, verificationId = null)
            }
            AuthIntent.ToggleSignUpMode -> updateState {
                it.copy(isSignUpMode = !it.isSignUpMode, errorMessage = null, noticeMessage = null, confirmPassword = "")
            }
            is AuthIntent.PhoneChanged -> updateState { it.copy(phoneNumber = intent.value, errorMessage = null) }
            is AuthIntent.OtpChanged -> updateState { it.copy(smsCode = intent.value, errorMessage = null) }
            is AuthIntent.EmailChanged -> updateState { it.copy(email = intent.value, errorMessage = null) }
            is AuthIntent.PasswordChanged -> updateState { it.copy(password = intent.value, errorMessage = null) }
            is AuthIntent.ConfirmPasswordChanged -> updateState { it.copy(confirmPassword = intent.value, errorMessage = null) }
            AuthIntent.TogglePasswordVisibility -> updateState { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            AuthIntent.ForgotPassword -> sendPasswordReset()
            AuthIntent.SubmitPrimary -> handleSubmit()
        }
    }

    private fun handleSubmit() {
        val state = currentState
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null, noticeMessage = null) }
            when (state.method) {
                AuthMethod.PHONE -> submitPhone(state)
                AuthMethod.EMAIL -> submitEmail(state)
            }
        }
    }

    private suspend fun submitPhone(state: AuthUiState) {
        val verId = state.verificationId
        if (verId == null) {
            if (state.phoneNumber.trim().length < 7) {
                updateState { it.copy(isLoading = false, errorMessage = "Enter your phone number with country code, e.g. +91 98765 43210.") }
                return
            }
            when (val res = authService.sendPhoneOtp(state.phoneNumber)) {
                is AppResult.Success -> updateState {
                    it.copy(isLoading = false, verificationId = res.data, noticeMessage = "We sent a 6-digit code to ${state.phoneNumber.trim()}.")
                }
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = friendlyAuthError(res.error.message)) }
            }
        } else {
            when (val res = authService.verifyPhoneOtp(verId, state.smsCode)) {
                is AppResult.Success -> syncSessionAndRoute()
                is AppResult.Error -> updateState { it.copy(isLoading = false, errorMessage = friendlyAuthError(res.error.message)) }
            }
        }
    }

    private suspend fun submitEmail(state: AuthUiState) {
        val email = state.email.trim()
        when {
            !email.contains("@") || !email.contains(".") -> return fail("Enter a valid email address.")
            state.password.length < MIN_PASSWORD_LENGTH -> return fail("Password must be at least $MIN_PASSWORD_LENGTH characters.")
            state.isSignUpMode && state.password != state.confirmPassword -> return fail("Passwords don't match.")
        }
        if (state.isSignUpMode) {
            when (val res = authService.signUpWithEmail(email, state.password)) {
                is AppResult.Success -> {
                    // Verify first: send the link, sign out, and bring them back to sign-in.
                    val sent = sendVerificationEmail()
                    authService.signOut()
                    updateState {
                        it.copy(
                            isLoading = false,
                            isSignUpMode = false,
                            password = "",
                            confirmPassword = "",
                            noticeMessage = if (sent) {
                                "Account created! We've sent a verification link to $email. Verify your email, then sign in below."
                            } else {
                                "Account created! Sign in once to get your verification email."
                            },
                        )
                    }
                }
                is AppResult.Error -> fail(friendlyAuthError(res.error.message))
            }
            return
        }
        when (val res = authService.signInWithEmail(email, state.password)) {
            is AppResult.Success -> if (res.data.isEmailVerified) {
                syncSessionAndRoute()
            } else {
                // Not verified yet: refresh the link (older one may be lost) and keep them on sign-in.
                val sent = sendVerificationEmail()
                authService.signOut()
                updateState {
                    it.copy(
                        isLoading = false,
                        password = "",
                        noticeMessage = if (sent) {
                            "Almost there! Please verify your email. We've sent a fresh link to $email. Tap it, then sign in again."
                        } else {
                            "Almost there! Please verify your email using the link we sent to $email, then sign in again."
                        },
                    )
                }
            }
            is AppResult.Error -> fail(friendlyAuthError(res.error.message))
        }
    }

    private fun sendPasswordReset() {
        val email = currentState.email.trim()
        if (!email.contains("@")) {
            updateState { it.copy(errorMessage = "Enter your email above, then tap Forgot password.", noticeMessage = null) }
            return
        }
        viewModelScope.launch {
            updateState { it.copy(isLoading = true, errorMessage = null, noticeMessage = null) }
            // Branded email from our backend; Firebase's default email if that isn't available.
            if (api.requestPasswordReset(email) !is AppResult.Success) authService.sendPasswordReset(email)
            // Same message whether or not the account exists, so emails can't be probed.
            updateState {
                it.copy(isLoading = false, noticeMessage = "If an account exists for $email, a password reset link is on its way.")
            }
        }
    }

    /** Branded email from our backend first; Firebase's default email if the backend can't send it. */
    private suspend fun sendVerificationEmail(): Boolean =
        api.requestVerificationEmail() is AppResult.Success || authService.sendEmailVerification() is AppResult.Success

    private fun fail(message: String) {
        updateState { it.copy(isLoading = false, errorMessage = message) }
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

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
    }
}

/** Firebase error text is technical; show riders what to do instead. */
internal fun friendlyAuthError(raw: String?): String {
    val message = raw.orEmpty().lowercase()
    return when {
        "already in use" in message -> "An account with this email already exists. Sign in instead."
        "incorrect" in message || "invalid_login" in message || "wrong-password" in message ||
            "no user record" in message || "invalid-credential" in message -> "Wrong email or password. Please try again."
        "badly formatted" in message -> "Enter a valid email address."
        "weak" in message || "at least 6" in message -> "Choose a stronger password (at least 6 characters)."
        "blocked" in message || "too many" in message -> "Too many attempts. Please wait a minute and try again."
        "network" in message || "unable to resolve" in message -> "No internet connection. Check your network and try again."
        "invalid verification code" in message || "sms code" in message -> "That code didn't match. Check the SMS and try again."
        raw.isNullOrBlank() -> "Something went wrong. Please try again."
        else -> raw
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

/** Landing / sign-in page: brand hero on top, sign-in card overlapping it. */
@Composable
fun AuthScreen(
    state: AuthUiState,
    onIntent: (AuthIntent) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandHero()
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .offset(y = (-36).dp)
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
            ) {
                SignInCard(state, onIntent)
            }
            Text(
                "A phone number is required on your rider profile to host or join rides.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .offset(y = (-24).dp)
                    .padding(horizontal = 32.dp)
                    .widthIn(max = 420.dp),
            )
        }
    }
}

@Composable
private fun BrandHero() {
    SystemBarIcons(darkIcons = false)
    val top = Color(0xFF1A73E8)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(BrandHeaderBrush, RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 60.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = CircleShape, color = Color.White, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.TwoWheeler, contentDescription = null, tint = top, modifier = Modifier.size(34.dp))
                }
            }
            Text("BikeRide", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "Ride together. Navigate together.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroPill(Icons.Default.Groups, "Group rides")
                HeroPill(Icons.Default.Map, "Live map")
                HeroPill(Icons.Default.Navigation, "Turn-by-turn")
            }
        }
    }
}

@Composable
private fun HeroPill(icon: ImageVector, text: String) {
    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
        }
    }
}

@Composable
private fun SignInCard(state: AuthUiState, onIntent: (AuthIntent) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
        Text(
            text = if (state.isSignUpMode) "Create your account" else "Welcome back, rider",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = if (state.isSignUpMode) "Join group rides near you in a minute." else "Sign in to find and host rides.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        state.noticeMessage?.let {
            NoticeBanner(it)
            Spacer(Modifier.height(14.dp))
        }

        MethodSelector(state.method, onIntent)
        Spacer(Modifier.height(16.dp))

        if (state.method == AuthMethod.PHONE) PhoneFields(state, onIntent) else EmailFields(state, onIntent)

        state.errorMessage?.let { err ->
            Spacer(Modifier.height(12.dp))
            StatusBanner(message = err, isError = true)
        }

        Spacer(Modifier.height(18.dp))
        PrimaryCtaButton(
            text = when {
                state.method == AuthMethod.PHONE && state.verificationId == null -> "Send code"
                state.method == AuthMethod.PHONE -> "Verify & continue"
                state.isSignUpMode -> "Create account"
                else -> "Sign in"
            },
            onClick = { onIntent(AuthIntent.SubmitPrimary) },
            isLoading = state.isLoading,
        )

        if (state.method == AuthMethod.EMAIL) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (state.isSignUpMode) "Already have an account?" else "New to BikeRide?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { onIntent(AuthIntent.ToggleSignUpMode) }) {
                    Text(if (state.isSignUpMode) "Sign in" else "Create account", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Friendly green note with a mail icon (account created, verify email, reset link sent). */
@Composable
private fun NoticeBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFE6F4EA),
        contentColor = Color(0xFF0D652D),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Default.MarkEmailRead, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MethodSelector(selectedMethod: AuthMethod, onIntent: (AuthIntent) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AuthMethod.entries.forEach { method ->
                val selected = selectedMethod == method
                Surface(
                    onClick = { onIntent(AuthIntent.SelectMethod(method)) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (method == AuthMethod.PHONE) Icons.Default.Phone else Icons.Default.Email,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (method == AuthMethod.PHONE) "Phone" else "Email",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneFields(state: AuthUiState, onIntent: (AuthIntent) -> Unit) {
    OutlinedTextField(
        value = state.phoneNumber,
        onValueChange = { onIntent(AuthIntent.PhoneChanged(it)) },
        label = { Text("Phone number") },
        placeholder = { Text("+91 98765 43210") },
        leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onIntent(AuthIntent.SubmitPrimary) }),
        shape = ModernInputShape,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.verificationId != null) {
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = state.smsCode,
            onValueChange = { onIntent(AuthIntent.OtpChanged(it)) },
            label = { Text("6-digit code") },
            leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onIntent(AuthIntent.SubmitPrimary) }),
            shape = ModernInputShape,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EmailFields(state: AuthUiState, onIntent: (AuthIntent) -> Unit) {
    OutlinedTextField(
        value = state.email,
        onValueChange = { onIntent(AuthIntent.EmailChanged(it)) },
        label = { Text("Email") },
        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        shape = ModernInputShape,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = state.password,
        onValueChange = { onIntent(AuthIntent.PasswordChanged(it)) },
        label = { Text("Password") },
        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
        trailingIcon = { PasswordEyeButton(state.isPasswordVisible, onIntent) },
        visualTransformation = passwordTransformation(state.isPasswordVisible),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = if (state.isSignUpMode) ImeAction.Next else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onIntent(AuthIntent.SubmitPrimary) }),
        supportingText = if (state.isSignUpMode) {
            { Text("At least 6 characters") }
        } else {
            null
        },
        shape = ModernInputShape,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.isSignUpMode) {
        Spacer(Modifier.height(6.dp))
        val mismatch = state.confirmPassword.isNotEmpty() && state.confirmPassword != state.password
        OutlinedTextField(
            value = state.confirmPassword,
            onValueChange = { onIntent(AuthIntent.ConfirmPasswordChanged(it)) },
            label = { Text("Confirm password") },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            trailingIcon = { PasswordEyeButton(state.isPasswordVisible, onIntent) },
            visualTransformation = passwordTransformation(state.isPasswordVisible),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onIntent(AuthIntent.SubmitPrimary) }),
            isError = mismatch,
            supportingText = if (mismatch) {
                { Text("Passwords don't match") }
            } else {
                null
            },
            shape = ModernInputShape,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(onClick = { onIntent(AuthIntent.ForgotPassword) }, enabled = !state.isLoading) {
                Text("Forgot password?")
            }
        }
    }
}

@Composable
private fun PasswordEyeButton(visible: Boolean, onIntent: (AuthIntent) -> Unit) {
    IconButton(onClick = { onIntent(AuthIntent.TogglePasswordVisibility) }) {
        Icon(
            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            contentDescription = if (visible) "Hide password" else "Show password",
        )
    }
}

private fun passwordTransformation(visible: Boolean): VisualTransformation =
    if (visible) VisualTransformation.None else PasswordVisualTransformation()

val authModule = module {
    viewModel { AuthViewModel(get(), get()) }
}
