package com.bikeride.core.location

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.telephony.TelephonyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.bikeride.core.model.DeviceTelemetrySnapshot
import com.bikeride.core.model.NetworkType
import java.util.Locale

private class AndroidDeviceTelemetryProvider(private val context: Context) : DeviceTelemetryProvider {
    override fun snapshot(): DeviceTelemetrySnapshot {
        val battery = runCatching {
            context.getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
        }.getOrNull()

        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val caps = runCatching { connectivity?.getNetworkCapabilities(connectivity.activeNetwork) }.getOrNull()
        val (type, level) = when {
            caps == null -> NetworkType.OFFLINE to 0
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI to wifiLevel(caps.signalStrength)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR to cellularLevel()
            else -> NetworkType.UNKNOWN to null
        }
        return DeviceTelemetrySnapshot(batteryPct = battery, networkType = type, signalLevel = level)
    }

    /** Maps Wi-Fi RSSI (dBm) to 0–4 bars. */
    private fun wifiLevel(rssi: Int): Int? = when {
        rssi == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED -> null
        rssi >= -55 -> 4
        rssi >= -66 -> 3
        rssi >= -77 -> 2
        rssi >= -88 -> 1
        else -> 0
    }

    // TelephonyManager.signalStrength needs no runtime permission (API 28+); the radio generation would.
    private fun cellularLevel(): Int? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.getSystemService(TelephonyManager::class.java)?.signalStrength?.level
        } else {
            null
        }
    }.getOrNull()
}

private class AndroidVoiceGuide(context: Context) : VoiceGuide {
    @Volatile private var ready = false
    private var languageApplied = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }

    override fun speak(text: String) {
        if (!ready) return
        if (!languageApplied) {
            runCatching { tts.language = Locale.getDefault() }
            languageApplied = true
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bikeride-nav")
    }

    override fun stop() {
        tts.stop()
    }

    override fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}

actual fun createDeviceTelemetryProvider(): DeviceTelemetryProvider =
    AndroidDeviceTelemetryProvider(AndroidLocationContextHolder.appContext)

actual fun createVoiceGuide(): VoiceGuide = AndroidVoiceGuide(AndroidLocationContextHolder.appContext)

@Composable
actual fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}
