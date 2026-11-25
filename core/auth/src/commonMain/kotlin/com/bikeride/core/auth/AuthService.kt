package com.bikeride.core.auth

import com.bikeride.core.common.AppResult
import kotlinx.coroutines.flow.StateFlow

data class AuthUserSession(
    val uid: String,
    val email: String? = null,
    val phoneNumber: String? = null,
)

/**
 * Platform-abstracted Firebase Auth & Push Token contract.
 * Android uses official Firebase BoM; iOS bridges cleanly to Firebase iOS Swift SDK.
 */
interface AuthService {
    val currentSession: StateFlow<AuthUserSession?>

    suspend fun signInWithEmail(email: String, password: String): AppResult<AuthUserSession>
    suspend fun signUpWithEmail(email: String, password: String): AppResult<AuthUserSession>
    suspend fun sendPhoneOtp(phoneNumber: String): AppResult<String> // returns verificationId
    suspend fun verifyPhoneOtp(verificationId: String, smsCode: String): AppResult<AuthUserSession>
    suspend fun getIdToken(forceRefresh: Boolean = false): String?
    suspend fun getPushToken(): String?
    fun platformName(): String
    suspend fun signOut(): AppResult<Unit>
}

expect fun createPlatformAuthService(): AuthService
