package com.bikeride.core.maps

import androidx.compose.runtime.Composable

/** Returns a launcher that opens the platform share sheet (WhatsApp, SMS, …) with plain text. */
@Composable
expect fun rememberShareTextLauncher(): (text: String) -> Unit
