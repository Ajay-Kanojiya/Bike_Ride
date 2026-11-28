package com.bikeride.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class FriendlyAuthErrorTest {
    @Test
    fun firebaseErrorsBecomeActionableMessages() {
        assertEquals(
            "Wrong email or password. Please try again.",
            friendlyAuthError("The supplied auth credential is incorrect, malformed or has expired."),
        )
        assertEquals(
            "An account with this email already exists. Sign in instead.",
            friendlyAuthError("The email address is already in use by another account."),
        )
        assertEquals(
            "No internet connection. Check your network and try again.",
            friendlyAuthError("A network error (such as timeout, interrupted connection or unreachable host) has occurred."),
        )
        assertEquals("Something went wrong. Please try again.", friendlyAuthError(null))
    }
}
