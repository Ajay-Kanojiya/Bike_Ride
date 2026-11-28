package com.bikeride.app

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun MainViewController(apiBaseUrl: String = DEFAULT_API_BASE_URL): UIViewController {
    initKoin(apiBaseUrl)
    return ComposeUIViewController {
        BikeRideApp()
    }
}
