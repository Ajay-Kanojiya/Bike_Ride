package com.bikeride.core.maps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Google Play services code scanner: system-provided camera UI, no CAMERA permission needed. */
@Composable
actual fun rememberQrScanLauncher(onResult: (QrScanResult) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onResult)
    return remember(context) {
        {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build()
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val text = barcode.rawValue
                    latest.value(if (text.isNullOrBlank()) QrScanResult.Failed("Could not read that QR code.") else QrScanResult.Scanned(text))
                }
                .addOnCanceledListener { latest.value(QrScanResult.Cancelled) }
                .addOnFailureListener { e ->
                    latest.value(QrScanResult.Failed(e.message ?: "QR scanner is unavailable on this device."))
                }
        }
    }
}
