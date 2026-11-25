package com.bikeride.app

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun MainViewController(apiBaseUrl: String = "http://192.168.1.151:8000"): UIViewController =
    ComposeUIViewController {
        BikeRideApp(apiBaseUrl = apiBaseUrl)
    }
