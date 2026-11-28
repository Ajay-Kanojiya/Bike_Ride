package com.bikeride.core.auth

import com.bikeride.core.common.AppResult
import kotlinx.coroutines.flow.StateFlow

data class AuthUserSession(
    val uid: String,
    val email: String? = null,
    val phoneNumber: String? = null,
    /** False only for email/password accounts whose inbox hasn't been confirmed (phone sign-in is verified by OTP). */
    val isEmailVerified: Boolean = true,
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

    /** Emails a Firebase password-reset link (no account enumeration: callers show the same message either way). */
    suspend fun sendPasswordReset(email: String): AppResult<Unit>

    /** Sends (or re-sends) the Firebase verification link to the signed-in email account. */
    suspend fun sendEmailVerification(): AppResult<Unit>

    /**
     * Reloads the account from Firebase after the user tapped the link. When verified, the ID token
     * is refreshed so the backend sees `email_verified = true`. Returns the latest verified flag.
     */
    suspend fun refreshEmailVerification(): AppResult<Boolean>
    suspend fun getIdToken(forceRefresh: Boolean = false): String?
    suspend fun getPushToken(): String?
    fun platformName(): String
    suspend fun signOut(): AppResult<Unit>
}

expect fun createPlatformAuthService(): AuthService
