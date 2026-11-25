package com.bikeride.core.common

/**
 * Typed domain result wrapper avoiding unchecked exception control flow across layers.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    val message: String

    data class Network(override val message: String = "Network error. Check your connection.") : AppError
    data class Unauthorized(override val message: String = "Session expired. Please sign in again.") : AppError
    data class KycRequired(override val message: String = "Government ID verification is required.") : AppError
    data class Validation(override val message: String) : AppError
    data class Conflict(override val message: String) : AppError
    data class Unknown(override val message: String = "Something went wrong.") : AppError
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Error -> this
}

inline fun <T> AppResult<T>.onSuccess(block: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) block(data)
    return this
}

inline fun <T> AppResult<T>.onError(block: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Error) block(error)
    return this
}
