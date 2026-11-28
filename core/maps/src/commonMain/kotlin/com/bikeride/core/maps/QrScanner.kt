package com.bikeride.core.maps

import androidx.compose.runtime.Composable

sealed interface QrScanResult {
    data class Scanned(val text: String) : QrScanResult
    data object Cancelled : QrScanResult
    data class Failed(val message: String) : QrScanResult
}

/**
 * Returns a launcher that opens the platform camera QR scanner (Google code scanner on Android,
 * AVFoundation on iOS) and reports the outcome to [onResult].
 */
@Composable
expect fun rememberQrScanLauncher(onResult: (QrScanResult) -> Unit): () -> Unit
