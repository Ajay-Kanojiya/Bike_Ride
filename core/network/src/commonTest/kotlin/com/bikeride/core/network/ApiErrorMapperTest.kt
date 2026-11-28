package com.bikeride.core.network

import com.bikeride.core.common.AppError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ApiErrorMapperTest {
    @Test
    fun serverDetailIsShownWithoutRawJson() {
        val error = ApiErrorMapper.fromHttp(409, """{"detail":"You're already riding “Ride to Lavasa”."}""")
        assertIs<AppError.Conflict>(error)
        assertEquals("You're already riding “Ride to Lavasa”.", error.message)
    }

    @Test
    fun machineCodesAreStrippedAndKnownCasesAreFriendly() {
        assertEquals("Not allowed here.", ApiErrorMapper.fromHttp(403, """{"detail":"SOME_CODE: Not allowed here."}""").message)
        assertIs<AppError.KycRequired>(ApiErrorMapper.fromHttp(403, """{"detail":"KYC_REQUIRED: verify"}"""))
        assertEquals(
            "Some details look incorrect. Please check them and try again.",
            ApiErrorMapper.fromHttp(422, """{"detail":[{"loc":["body","email"],"msg":"String should match pattern"}]}""").message,
        )
        assertEquals(
            "BikeRide is having trouble right now. Please try again in a moment.",
            ApiErrorMapper.fromHttp(500, "<html>Internal Server Error</html>").message,
        )
        assertEquals("Your session has expired. Please sign in again.", ApiErrorMapper.fromHttp(401, "").message)
    }

    @Test
    fun networkFailuresNeverLeakExceptionText() {
        val error = ApiErrorMapper.fromThrowable(IllegalStateException("java.net.UnknownHostException: 10.0.0.1"))
        assertIs<AppError.Network>(error)
        assertEquals("Can't reach BikeRide. Check your internet connection and try again.", error.message)
    }
}
