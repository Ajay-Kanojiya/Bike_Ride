package com.bikeride.core.location

import androidx.compose.runtime.Composable
import com.bikeride.core.model.DeviceTelemetrySnapshot

/** Reads battery level and network connectivity for sharing with the riding group. */
interface DeviceTelemetryProvider {
    fun snapshot(): DeviceTelemetrySnapshot
}

/** Spoken turn-by-turn prompts (Android TextToSpeech / iOS AVSpeechSynthesizer). */
interface VoiceGuide {
    fun speak(text: String)
    fun stop()
    fun shutdown()
}

expect fun createDeviceTelemetryProvider(): DeviceTelemetryProvider

expect fun createVoiceGuide(): VoiceGuide

/** Keeps the display awake while this composable is in the composition (e.g. during navigation). */
@Composable
expect fun KeepScreenOn()
