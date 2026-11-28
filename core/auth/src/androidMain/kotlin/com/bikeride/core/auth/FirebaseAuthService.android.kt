package com.bikeride.core.auth

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

private class AndroidFirebaseAuthService : AuthService {
    private fun authOrNull(): FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()

    private val _session = MutableStateFlow(authOrNull()?.currentUser?.toSession())
    override val currentSession: StateFlow<AuthUserSession?> = _session.asStateFlow()

    init {
        authOrNull()?.addAuthStateListener { firebaseAuth ->
            _session.value = firebaseAuth.currentUser?.toSession()
        }
    }

    private fun requireAuth(): FirebaseAuth =
        authOrNull()
            ?: error("Firebase is not configured. Add composeApp/google-services.json and rebuild.")

    override suspend fun signInWithEmail(email: String, password: String): AppResult<AuthUserSession> =
        runAuthCall {
            val user = requireAuth().signInWithEmailAndPassword(email.trim(), password).await().user
                ?: error("No Firebase user returned")
            user.toSession().also { _session.value = it }
        }

    override suspend fun signUpWithEmail(email: String, password: String): AppResult<AuthUserSession> =
        runAuthCall {
            val user = requireAuth().createUserWithEmailAndPassword(email.trim(), password).await().user
                ?: error("No Firebase user returned")
            user.toSession().also { _session.value = it }
        }

    override suspend fun sendPhoneOtp(phoneNumber: String): AppResult<String> {
        if (authOrNull() == null) {
            return AppResult.Error(
                AppError.Validation("Firebase is not configured. Add composeApp/google-services.json and rebuild.")
            )
        }
        // Activity-bound PhoneAuthOptions.Builder trigger is wired via Android PhoneAuthActivityBridge
        return PhoneAuthBridge.sendOtp(phoneNumber.trim())
    }

    override suspend fun verifyPhoneOtp(verificationId: String, smsCode: String): AppResult<AuthUserSession> =
        runAuthCall {
            val credential = PhoneAuthProvider.getCredential(verificationId, smsCode.trim())
            val user = requireAuth().signInWithCredential(credential).await().user
                ?: error("No Firebase user returned")
            user.toSession().also { _session.value = it }
        }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> = runAuthCall {
        requireAuth().sendPasswordResetEmail(email.trim()).await()
        Unit
    }

    override suspend fun sendEmailVerification(): AppResult<Unit> = runAuthCall {
        val user = requireAuth().currentUser ?: error("Sign in first.")
        user.sendEmailVerification().await()
        Unit
    }

    override suspend fun refreshEmailVerification(): AppResult<Boolean> = runAuthCall {
        val user = requireAuth().currentUser ?: error("Sign in first.")
        user.reload().await()
        val refreshed = requireAuth().currentUser ?: error("Sign in first.")
        // A token minted before verification still says email_verified=false; mint a new one.
        if (refreshed.isEmailVerified) refreshed.getIdToken(true).await()
        refreshed.toSession().also { _session.value = it }.isEmailVerified
    }

    override suspend fun getIdToken(forceRefresh: Boolean): String? =
        runCatching { authOrNull()?.currentUser?.getIdToken(forceRefresh)?.await()?.token }.getOrNull()

    override suspend fun getPushToken(): String? =
        runCatching {
            if (authOrNull() == null) return@runCatching null
            FirebaseMessaging.getInstance().token.await()
        }.getOrNull()

    override fun platformName(): String = "ANDROID"

    override suspend fun signOut(): AppResult<Unit> = runAuthCall {
        authOrNull()?.signOut()
        _session.value = null
    }

    private inline fun <T> runAuthCall(block: () -> T): AppResult<T> = try {
        AppResult.Success(block())
    } catch (t: Throwable) {
        AppResult.Error(AppError.Unauthorized(t.message ?: "Authentication failed"))
    }
}

private fun com.google.firebase.auth.FirebaseUser.toSession(): AuthUserSession = AuthUserSession(
    uid = uid,
    email = email,
    phoneNumber = phoneNumber,
    isEmailVerified = isEmailVerified || providerData.none { it.providerId == EMAIL_PASSWORD_PROVIDER },
)

private const val EMAIL_PASSWORD_PROVIDER = "password"

/**
 * Activity-scoped hook registered by MainActivity so Phone OTP can attach the foreground Activity
 * cleanly without leaking Android Context into ViewModels.
 */
object PhoneAuthBridge {
    var otpSender: (suspend (String) -> AppResult<String>)? = null

    suspend fun sendOtp(phoneNumber: String): AppResult<String> =
        otpSender?.invoke(phoneNumber)
            ?: AppResult.Error(AppError.Validation("Phone OTP requires an active Android Activity."))
}

actual fun createPlatformAuthService(): AuthService = AndroidFirebaseAuthService()
