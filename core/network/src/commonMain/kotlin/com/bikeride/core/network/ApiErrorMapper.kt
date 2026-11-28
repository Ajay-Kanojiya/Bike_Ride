package com.bikeride.core.network

import com.bikeride.core.common.AppError
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns HTTP failures and exceptions into short messages riders can act on. The backend already
 * writes human `detail` text, so that is preferred; raw JSON and stack-trace text never reach the UI.
 */
internal object ApiErrorMapper {
    private val json = Json { ignoreUnknownKeys = true }

    // Machine-readable prefixes the backend puts in front of some messages ("EMAIL_NOT_VERIFIED: ...").
    private val codePrefix = Regex("^[A-Z_]{3,}:\\s*")

    fun fromHttp(status: Int, body: String): AppError {
        val detail = extractDetail(body)
        return when {
            status == 401 -> AppError.Unauthorized("Your session has expired. Please sign in again.")
            status == 403 && "KYC_REQUIRED" in body -> AppError.KycRequired()
            status == 403 && "EMAIL_NOT_VERIFIED" in body ->
                AppError.Unauthorized("Please verify your email first. Check your inbox for the link, then sign in again.")
            status == 403 -> AppError.Unknown(detail ?: "You don't have permission to do that.")
            status == 404 -> AppError.Unknown(detail ?: "We couldn't find that. It may have been removed.")
            status == 409 -> AppError.Conflict(detail ?: "That can't be done right now. Please refresh and try again.")
            status == 422 -> AppError.Validation("Some details look incorrect. Please check them and try again.")
            status == 400 -> AppError.Validation(detail ?: "Some details look incorrect. Please check them and try again.")
            status == 429 -> AppError.Unknown("Too many attempts. Please wait a moment and try again.")
            status >= 500 -> AppError.Unknown("BikeRide is having trouble right now. Please try again in a moment.")
            else -> AppError.Unknown(detail ?: "Something went wrong. Please try again.")
        }
    }

    fun fromThrowable(t: Throwable): AppError = when (t) {
        is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException ->
            AppError.Network("The connection is slow. Please check your internet and try again.")
        else -> AppError.Network("Can't reach BikeRide. Check your internet connection and try again.")
    }

    /** `{"detail": "..."}` or FastAPI's `{"detail": [{"msg": "..."}]}`; null for non-JSON / empty bodies. */
    fun extractDetail(body: String): String? {
        val element = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val text = when (val detail = element["detail"]) {
            is JsonPrimitive -> detail.content
            is JsonArray -> (detail.firstOrNull() as? JsonObject)?.get("msg")?.jsonPrimitive?.content
            is JsonObject -> detail.jsonObject["message"]?.jsonPrimitive?.content
            else -> null
        }
        return text?.replace(codePrefix, "")?.trim()?.takeIf { it.isNotEmpty() }
    }
}
