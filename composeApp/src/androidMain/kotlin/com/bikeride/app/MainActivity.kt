package com.bikeride.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bikeride.core.auth.PhoneAuthBridge
import com.bikeride.core.common.AppError
import com.bikeride.core.common.AppResult
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        PhoneAuthBridge.otpSender = { phoneNumber ->
            suspendCancellableCoroutine { cont ->
                val options = PhoneAuthOptions.newBuilder(FirebaseAuth.getInstance())
                    .setPhoneNumber(phoneNumber)
                    .setTimeout(60L, TimeUnit.SECONDS)
                    .setActivity(this)
                    .setCallbacks(
                        object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                            override fun onVerificationCompleted(credential: PhoneAuthCredential) = Unit

                            override fun onVerificationFailed(e: FirebaseException) {
                                if (cont.isActive) {
                                    cont.resumeWith(
                                        Result.success(
                                            AppResult.Error(AppError.Validation(e.message ?: "OTP failed"))
                                        )
                                    )
                                }
                            }

                            override fun onCodeSent(
                                verificationId: String,
                                token: PhoneAuthProvider.ForceResendingToken,
                            ) {
                                if (cont.isActive) {
                                    cont.resumeWith(Result.success(AppResult.Success(verificationId)))
                                }
                            }
                        }
                    )
                    .build()
                PhoneAuthProvider.verifyPhoneNumber(options)
            }
        }

        DeepLinkInbox.offer(intent?.dataString)
        setContent {
            BikeRideApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DeepLinkInbox.offer(intent.dataString)
    }

    override fun onDestroy() {
        PhoneAuthBridge.otpSender = null
        super.onDestroy()
    }
}
