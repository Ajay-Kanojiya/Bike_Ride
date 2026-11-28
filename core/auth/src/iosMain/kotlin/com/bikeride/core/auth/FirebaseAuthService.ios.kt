package com.bikeride.core.auth

import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Registered from Swift (`iOSApp.swift`) using official FirebaseAuth & FirebaseMessaging iOS SDKs.
 */
interface IosFirebaseAuthBridge {
    fun currentSession(): AuthUserSession?
    fun signInWithEmail(email: String, password: String, onResult: (AuthUserSession?, String?) -> Unit)
    fun signUpWithEmail(email: String, password: String, onResult: (AuthUserSession?, String?) -> Unit)
    fun sendPhoneOtp(phoneNumber: String, onResult: (String?, String?) -> Unit)
    fun verifyPhoneOtp(verificationId: String, smsCode: String, onResult: (AuthUserSession?, String?) -> Unit)
    fun fetchIdToken(forceRefresh: Boolean, onResult: (String?) -> Unit)
    /** `Auth.auth().sendPasswordReset(withEmail:)`; error message or null. */
    fun sendPasswordReset(email: String, onResult: (String?) -> Unit)
    /** `Auth.auth().currentUser?.sendEmailVerification`; error message or null. */
    fun sendEmailVerification(onResult: (String?) -> Unit)
    /** Reloads the user (and force-refreshes the ID token when verified); returns the session or an error. */
    fun reloadUser(onResult: (AuthUserSession?, String?) -> Unit)
    fun fetchFcmToken(onResult: (String?) -> Unit)
    fun signOut(): String?
}

object IosFirebaseRegistry {
    var bridge: IosFirebaseAuthBridge? = null
}

private class IosFirebaseAuthService : AuthService {
    private val _session = MutableStateFlow(IosFirebaseRegistry.bridge?.currentSession())
    override val currentSession: StateFlow<AuthUserSession?> = _session.asStateFlow()

    override suspend fun signInWithEmail(email: String, password: String): AppResult<AuthUserSession> =
        awaitBridge { bridge, resume ->
            bridge.signInWithEmail(email.trim(), password) { session, error ->
                if (session != null) {
                    _session.value = session
                    resume(AppResult.Success(session))
                } else {
                    resume(AppResult.Error(AppError.Unauthorized(error ?: "Sign-in failed")))
                }
            }
        }

    override suspend fun signUpWithEmail(email: String, password: String): AppResult<AuthUserSession> =
        awaitBridge { bridge, resume ->
            bridge.signUpWithEmail(email.trim(), password) { session, error ->
                if (session != null) {
                    _session.value = session
                    resume(AppResult.Success(session))
                } else {
                    resume(AppResult.Error(AppError.Unauthorized(error ?: "Sign-up failed")))
                }
            }
        }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> =
        awaitBridge { bridge, resume ->
            bridge.sendPasswordReset(email.trim()) { error ->
                resume(if (error == null) AppResult.Success(Unit) else AppResult.Error(AppError.Network(error)))
            }
        }

    override suspend fun sendEmailVerification(): AppResult<Unit> =
        awaitBridge { bridge, resume ->
            bridge.sendEmailVerification { error ->
                resume(if (error == null) AppResult.Success(Unit) else AppResult.Error(AppError.Network(error)))
            }
        }

    override suspend fun refreshEmailVerification(): AppResult<Boolean> =
        awaitBridge { bridge, resume ->
            bridge.reloadUser { session, error ->
                if (session != null) {
                    _session.value = session
                    resume(AppResult.Success(session.isEmailVerified))
                } else {
                    resume(AppResult.Error(AppError.Network(error ?: "Could not check verification")))
                }
            }
        }

    override suspend fun sendPhoneOtp(phoneNumber: String): AppResult<String> =
        awaitBridge { bridge, resume ->
            bridge.sendPhoneOtp(phoneNumber.trim()) { verificationId, error ->
                if (verificationId != null) {
                    resume(AppResult.Success(verificationId))
                } else {
                    resume(AppResult.Error(AppError.Validation(error ?: "OTP dispatch failed")))
                }
            }
        }

    override suspend fun verifyPhoneOtp(verificationId: String, smsCode: String): AppResult<AuthUserSession> =
        awaitBridge { bridge, resume ->
            bridge.verifyPhoneOtp(verificationId, smsCode.trim()) { session, error ->
                if (session != null) {
                    _session.value = session
                    resume(AppResult.Success(session))
                } else {
                    resume(AppResult.Error(AppError.Unauthorized(error ?: "OTP verification failed")))
                }
            }
        }

    override suspend fun getIdToken(forceRefresh: Boolean): String? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val bridge = IosFirebaseRegistry.bridge
            if (bridge == null) {
                cont.resumeWith(Result.success(null))
                return@suspendCancellableCoroutine
            }
            bridge.fetchIdToken(forceRefresh) { token ->
                cont.resumeWith(Result.success(token))
            }
        }

    override suspend fun getPushToken(): String? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val bridge = IosFirebaseRegistry.bridge
            if (bridge == null) {
                cont.resumeWith(Result.success(null))
                return@suspendCancellableCoroutine
            }
            bridge.fetchFcmToken { token ->
                cont.resumeWith(Result.success(token))
            }
        }

    override fun platformName(): String = "IOS"

    override suspend fun signOut(): AppResult<Unit> {
        val err = IosFirebaseRegistry.bridge?.signOut()
        _session.value = null
        return if (err == null) AppResult.Success(Unit) else AppResult.Error(AppError.Unknown(err))
    }

    private suspend fun <T> awaitBridge(
        block: (IosFirebaseAuthBridge, (AppResult<T>) -> Unit) -> Unit,
    ): AppResult<T> = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val bridge = IosFirebaseRegistry.bridge
        if (bridge == null) {
            cont.resumeWith(
                Result.success(AppResult.Error(AppError.Unknown("Firebase iOS bridge not registered.")))
            )
            return@suspendCancellableCoroutine
        }
        block(bridge) { result -> cont.resumeWith(Result.success(result)) }
    }
}

actual fun createPlatformAuthService(): AuthService = IosFirebaseAuthService()
