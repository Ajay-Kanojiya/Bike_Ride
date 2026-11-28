package com.bikeride.core.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.bikeride.core.model.DeviceTelemetrySnapshot
import com.bikeride.core.model.NetworkType
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.CoreTelephony.CTRadioAccessTechnologyCDMA1x
import platform.CoreTelephony.CTRadioAccessTechnologyEdge
import platform.CoreTelephony.CTRadioAccessTechnologyGPRS
import platform.CoreTelephony.CTRadioAccessTechnologyLTE
import platform.CoreTelephony.CTRadioAccessTechnologyNR
import platform.CoreTelephony.CTRadioAccessTechnologyNRNSA
import platform.CoreTelephony.CTTelephonyNetworkInfo
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.darwin.dispatch_get_main_queue

/** Process-wide NWPathMonitor tracking whether the active path is Wi-Fi, cellular or offline. */
private object IosNetworkPathTracker {
    var current: NetworkType = NetworkType.UNKNOWN
        private set

    init {
        val monitor = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(monitor) { path ->
            current = when {
                nw_path_get_status(path) != nw_path_status_satisfied -> NetworkType.OFFLINE
                nw_path_uses_interface_type(path, nw_interface_type_wifi) -> NetworkType.WIFI
                nw_path_uses_interface_type(path, nw_interface_type_cellular) -> NetworkType.CELLULAR
                else -> NetworkType.UNKNOWN
            }
        }
        nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
        nw_path_monitor_start(monitor)
    }
}

private class IosDeviceTelemetryProvider : DeviceTelemetryProvider {
    private val telephony = CTTelephonyNetworkInfo()

    init {
        UIDevice.currentDevice.batteryMonitoringEnabled = true
        IosNetworkPathTracker.current
    }

    override fun snapshot(): DeviceTelemetrySnapshot {
        val level = UIDevice.currentDevice.batteryLevel
        val battery = if (level < 0f) null else (level * 100).toInt().coerceIn(0, 100)
        val type = when (val path = IosNetworkPathTracker.current) {
            NetworkType.CELLULAR -> cellularGeneration() ?: NetworkType.CELLULAR
            else -> path
        }
        // iOS exposes no public API for signal bars.
        return DeviceTelemetrySnapshot(batteryPct = battery, networkType = type, signalLevel = null)
    }

    private fun cellularGeneration(): NetworkType? {
        val radios = telephony.serviceCurrentRadioAccessTechnology?.values?.map { it as? String } ?: return null
        return when {
            radios.any { it == CTRadioAccessTechnologyNR || it == CTRadioAccessTechnologyNRNSA } -> NetworkType.CELLULAR_5G
            radios.any { it == CTRadioAccessTechnologyLTE } -> NetworkType.CELLULAR_4G
            radios.any { it == CTRadioAccessTechnologyEdge || it == CTRadioAccessTechnologyGPRS || it == CTRadioAccessTechnologyCDMA1x } ->
                NetworkType.CELLULAR_2G
            radios.any { it != null } -> NetworkType.CELLULAR_3G
            else -> null
        }
    }
}

private class IosVoiceGuide : VoiceGuide {
    private val synthesizer = AVSpeechSynthesizer()

    override fun speak(text: String) {
        synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        synthesizer.speakUtterance(AVSpeechUtterance(string = text))
    }

    override fun stop() {
        synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    override fun shutdown() = stop()
}

actual fun createDeviceTelemetryProvider(): DeviceTelemetryProvider = IosDeviceTelemetryProvider()

actual fun createVoiceGuide(): VoiceGuide = IosVoiceGuide()

@Composable
actual fun KeepScreenOn() {
    DisposableEffect(Unit) {
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}
